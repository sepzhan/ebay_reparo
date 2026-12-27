<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils"%>
<%@page import="java.util.Map"%>
<%@page import="java.util.TreeSet"%>
<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="com.ebay.cloud.reparo.api.data.Entity"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse"%>
<%@page import="com.ebay.cloud.reparo.config.PaasContext"%>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants"%>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer"%>
<%@page import="com.ebay.cloud.reparo.util.DateUtil"%>
<%@include file="../../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>

<jsp:include page="../navbar.jsp">
	<jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
	<div class="span11 box" style="margin: 4px">
		<div class="box-header" style="background: #EFEFEF">
			<i class="icon-barcode"></i> Reboot Self Service Editor
		</div>
		<div class="box-table">
			<div class="content-inner">
				This tool manages all the C3 servers that are allowed to be
				rebootable by the end users. All the C3 servers listed uploaded will
				show in the reboot self service portal when the user belongs to the
				DL owner listed in the allowed tenants.
				<p>
				<p>
				<h3>Current</h3>
				<b>Rebootable Servers: </b>
			<% if((result != null) && result.getResult().size() > 0 && result.getResult().get(0) != null
					  && result.getResult().get(0).getChildren("server") != null){ %>
				<table id="sTable"
					class="tablesorter table table-bordered table-striped table-condensed">
					<thead>
						<tr>
							<th>Servers</th>
					</thead>
					<tbody>

			<%
					List<Entity> servers = result.getResult().get(0).getChildren("server");
					int count = servers.size();
					for (int i = 0; i< count;){  %>
						<tr>
							<% for(int j =0; j< 3; j++){ %>

							<td width="33%"><%= i>= count ? "" : servers.get(i).getName()%></td>
							<%  i++;
								} %>
						</tr>
					<% } %>
					</tbody>
				</table>
			<% } %>
				<p>
					<b>Allowed Tenants: </b>
			<% if((result != null) && result.getResult().size() > 0 && result.getResult().get(0) != null
				&& result.getResult().get(0).getChildren("tenant") != null){ %>

				<table id="sTable"
					class="tablesorter table table-bordered table-striped table-condensed">
					<thead>
						<tr>
							<th>Tenant ID</th>
							<th>Tenant Name</th>
							<th>Owner DL</th>
					</thead>
					<tbody>

					<%
					List<Entity> tenants = result.getResult().get(0).getChildren("tenant");
					for (Entity tenant: tenants){  %>
						<tr>
							<td><%= tenant.getName() %></td>
							<td><%= tenant.get("tenantName") %></td>
							<td><%= tenant.get("ownerDL") %></td>
						</tr>
					<% } %>
					</tbody>
				</table>
			<% } %>
				<br />
				<br />
				<H3>Update</H3>
				<form method="POST"
					action="/reparo/remediate/uploadrebootserviceinfo"
					onsubmit="if($('#servers').val() == '' || $('#tenants'.val() == '')) {alert('Please enter one or more servers');return false}">
					<table border=0 cellpadding=2 cellspacing=2>
						<tr valign=top>
							<td><b>Rebootable Servers: </b>Fill in the list of
								rebootable servers separated by ";"<br /></td>
						</tr>
						<tr>
							<td><textarea name="servers" rows="12"
									placeholder="slc5b03c-0mbt; or slc5b03c-0mbt.stratus.slc.ebay.com"
									required style="width: 100%;"></textarea></td>
						</tr>

						<tr valign=top>
							<td><b>Allowed Tenants: </b>Fill in the list with
								TenantID/TenantName/Allowed DL to operate, separated by return<br /></td>
						</tr>
						<tr>
							<td><textarea name="tenants" rows="12"
									placeholder="02bcc693598f4943b9c3871cc02cfe25/mae-elasticsearch/DL-eBay-SHA-COE-PE-PaaS-Provisioning"
									required style="width: 100%;"></textarea></td>
						</tr>

					</table>
					<input class="btn btn-primary"
						style="position: relative; top: 10px; width: 260px" type="submit"
						value="Update Servers/Tenants list">
				</form>
			</div>
		</div>
	</div>
</div>
<%@include file="../../apifooter.jsp"%>
